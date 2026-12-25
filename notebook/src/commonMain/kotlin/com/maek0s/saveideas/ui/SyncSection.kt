package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.application.sync.SyncStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private const val SIGN_IN_FAILED = "No se ha podido entrar con Google. Inténtalo de nuevo."
private const val MINUTE = 60_000L
private const val TITLE_LIMIT = 60

/** How often the time since the last synchronization is looked at again. */
private const val NOTICE_REFRESH = 10_000L

/** What the synchronization is doing, as the user reads it; null when there is nothing to say. */
internal fun syncNotice(status: SyncStatus, now: Long): String? = when (status) {
    SyncStatus.SignedOut -> null
    is SyncStatus.Ready -> status.lastSyncedAt?.let { "Actualizado ${elapsedText(now - it)}" } ?: "Todavía no se ha sincronizado."
    SyncStatus.Working -> "Sincronizando…"
    SyncStatus.Offline -> "Sin conexión. Se sincronizará después."
    SyncStatus.Expired -> "Vuelve a entrar con Google."
    SyncStatus.UpdateRequired -> "Actualiza SaveIdeas para seguir sincronizando."
    is SyncStatus.TooLong -> "“${shortTitle(status.title)}” es demasiado larga para sincronizarla."
}

/** Negative when the clock was put back, which counts as now. */
private fun elapsedText(millis: Long): String {
    val minutes = millis / MINUTE
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "ahora mismo"
        hours < 1 -> ago(minutes, "minuto")
        days < 1 -> ago(hours, "hora")
        else -> ago(days, "día")
    }
}

private fun ago(count: Long, unit: String) = "hace $count $unit${if (count == 1L) "" else "s"}"

private fun shortTitle(title: String): String {
    if (title.length <= TITLE_LIMIT) return title
    val start = title.take(TITLE_LIMIT - 1)
    // Half a character, for example of an emoji, would be shown as a strange sign.
    return (if (start.last().isHighSurrogate()) start.dropLast(1) else start).trimEnd() + "…"
}

/**
 * With an account, also when it is offline or expired, the deletion ends up reaching the other devices. While
 * [confirming] another account nothing is sent to it.
 */
internal fun deletionNotice(signedIn: Boolean, confirming: Boolean): String =
    if (signedIn && !confirming) "La idea se eliminará de todos tus dispositivos." else "La idea se eliminará de este dispositivo."

/** Google may not give the [email]. */
internal fun otherAccountNotice(email: String): String =
    "Las ideas de este dispositivo se subirán a ${email.ifBlank { "otra cuenta" }}."

/**
 * Enters and leaves the account of [sync]. It must live as long as the app is on screen and not only the connection
 * screen: the user may go back to the ideas while the browser is open.
 */
@Stable
internal class SyncAccess(val sync: NotebookSync, private val scope: CoroutineScope) {
    private var attempt: Job? = null

    /** True while the browser is open or its answer is being checked. */
    var signingIn by mutableStateOf(false)
        private set
    var signingOut by mutableStateOf(false)
        private set
    var issue by mutableStateOf<String?>(null)
        private set

    /** True when the session was closed but is still stored in this device; [signOut] tries again. */
    var sessionLeft by mutableStateOf(false)
        private set

    /** Also while an earlier one waits, which is cancelled: the user may have closed the browser. */
    fun signIn() {
        attempt?.cancel()
        issue = null
        sessionLeft = false
        signingIn = true
        val next = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            try {
                val failure = signInIssue()
                // An earlier one that already had its code may fail much later.
                if (attempt === self) issue = failure
            } finally {
                if (attempt === self) signingIn = false
            }
        }
        attempt = next
        next.start()
    }

    private suspend fun signInIssue(): String? = try {
        sync.signIn()
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failed: SignInFailed) {
        failed.message
    } catch (_: Exception) {
        SIGN_IN_FAILED
    }

    fun signOut() {
        if (signingOut) return
        attempt?.cancel()
        attempt = null
        signingIn = false
        issue = null
        signingOut = true
        scope.launch {
            try {
                sync.signOut()
                sessionLeft = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                sessionLeft = true
            } finally {
                signingOut = false
            }
        }
    }

    fun acceptAccount() {
        scope.launch { sync.acceptAccount() }
    }

    /** Shows the failure of a sign-in whose screen had closed, only once. */
    fun showUnseenFailure() {
        if (!sync.signInFailed.value) return
        issue = SIGN_IN_FAILED
        sync.forgetSignInFailure()
    }

    /** What was already read is not shown again. */
    fun leaveScreen() {
        issue = null
    }
}

@Composable
internal fun rememberSyncAccess(sync: NotebookSync?): SyncAccess? {
    val scope = rememberCoroutineScope()
    return remember(sync, scope) { sync?.let { SyncAccess(it, scope) } }
}

/** The synchronization part of the connection screen. */
@Composable
internal fun SyncSection(access: SyncAccess) {
    val sync = access.sync
    val user by sync.account.user.collectAsState()
    val status by sync.status.collectAsState()
    val confirming by sync.confirmAccount.collectAsState()
    val unseenFailure by sync.signInFailed.collectAsState()
    var now by remember { mutableStateOf(currentMillis()) }
    LaunchedEffect(status) {
        while (true) {
            now = currentMillis()
            delay(NOTICE_REFRESH)
        }
    }
    LaunchedEffect(unseenFailure) { access.showUnseenFailure() }
    DisposableEffect(access) { onDispose(access::leaveScreen) }
    val announced = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NotebookText("Sincronización", Modifier.semantics { heading() }, role = TextRole.Card)
        val account = user
        if (account == null) {
            NotebookText("Tus ideas en el móvil y en el PC.", color = notebookColors.secondary)
            if (access.sessionLeft) {
                NotebookText(
                    "Has cerrado la sesión, pero no se ha podido borrar de este dispositivo.",
                    announced, color = notebookColors.danger,
                )
            }
        } else if (confirming) {
            NotebookText(otherAccountNotice(account.email), announced)
        } else {
            if (account.email.isNotBlank()) NotebookText(account.email)
            SyncNotice(status, now)
        }
        access.issue?.let { NotebookText(it, announced, color = notebookColors.danger) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val enabled = !access.signingOut
            when {
                account != null && confirming -> NotebookButton("Continuar", access::acceptAccount, enabled = enabled)
                account != null && status != SyncStatus.Expired ->
                    NotebookButton("Sincronizar ahora", sync::syncNow, enabled = enabled, style = ActionStyle.Secondary)
                access.signingIn -> {
                    NotebookButton("Esperando al navegador…", {}, enabled = false)
                    NotebookButton("Volver a intentar", access::signIn, enabled = enabled, style = ActionStyle.Secondary)
                }
                else -> NotebookButton("Entrar con Google", access::signIn, enabled = enabled)
            }
            if (account != null) {
                NotebookButton("Cerrar sesión", access::signOut, enabled = enabled, style = ActionStyle.Quiet)
            } else if (access.sessionLeft) {
                NotebookButton("Borrar sesión", access::signOut, enabled = enabled, style = ActionStyle.Secondary)
            }
        }
        if (account != null) {
            NotebookText(
                "Al cerrar sesión, tus ideas se quedan en este dispositivo.",
                role = TextRole.Small, color = notebookColors.secondary,
            )
        }
    }
}

@Composable
private fun SyncNotice(status: SyncStatus, now: Long) {
    val problem = status == SyncStatus.Expired || status == SyncStatus.UpdateRequired || status is SyncStatus.TooLong
    // The rest changes every minute, too often to be read aloud.
    val announced = if (problem || status == SyncStatus.Offline) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    syncNotice(status, now)?.let {
        NotebookText(it, announced, color = if (problem) notebookColors.danger else notebookColors.secondary)
    }
}
