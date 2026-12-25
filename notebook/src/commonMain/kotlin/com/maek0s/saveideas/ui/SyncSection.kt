package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlin.random.Random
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
 * [confirming] another account nothing is sent to it, but the one that was [synchronizedBefore] may come back.
 */
internal fun deletionNotice(signedIn: Boolean, confirming: Boolean, synchronizedBefore: Boolean): String = when {
    signedIn && !confirming -> "La idea se eliminará de todos tus dispositivos."
    synchronizedBefore ->
        "La idea se eliminará de este dispositivo y, si vuelves a entrar con la misma cuenta, también de los demás."
    else -> "La idea se eliminará de este dispositivo."
}

/** Google may not give the [email]. */
internal fun otherAccountNotice(email: String): String =
    "Las ideas de este dispositivo se subirán a ${email.ifBlank { "otra cuenta" }}."

/** How an action of the user ended. Two with the same text are different ones. */
internal class AccessResult(val text: String, val failed: Boolean = true)

/**
 * Enters and leaves the account of [sync]. There is one for every screen of the app, and its [scope], in the main
 * thread, outlives them: Android opens a screen again when it is rotated, and the user may leave it while the browser
 * is open.
 */
@Stable
class SyncAccess(val sync: NotebookSync, private val scope: CoroutineScope) {
    private var attempt: Job? = null

    /** True while the browser is open or its answer is being checked. */
    internal var signingIn by mutableStateOf(false)
        private set
    internal var signingOut by mutableStateOf(false)
        private set
    internal var result by mutableStateOf<AccessResult?>(null)
        private set

    /** The screen that showed [result]. */
    private var reader: Long? = null

    /** True when the session was closed but is still stored in this device; [signOut] tries again. */
    internal var sessionLeft by mutableStateOf(false)
        private set

    /** True from an action of the user until its result has been read aloud. */
    internal var awaitingResult by mutableStateOf(false)
        private set

    /** Also while an earlier one waits, which is cancelled: the user may have closed the browser. */
    internal fun signIn() {
        attempt?.cancel()
        result = null
        signingIn = true
        awaitingResult = true
        val next = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            try {
                val failure = signInIssue()
                // An earlier one that already had its code may fail much later.
                if (attempt === self) show(failure?.let(::AccessResult))
            } finally {
                if (attempt === self) signingIn = false
            }
        }
        attempt = next
        next.start()
    }

    private suspend fun signInIssue(): String? = try {
        sync.signIn()
        // Its place in the device is now taken by the new one.
        sessionLeft = false
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failed: SignInFailed) {
        failed.message
    } catch (_: Exception) {
        SIGN_IN_FAILED
    }

    internal fun signOut() {
        if (signingOut) return
        attempt?.cancel()
        attempt = null
        signingIn = false
        result = null
        signingOut = true
        scope.launch {
            try {
                sync.signOut()
                sessionLeft = false
                show(AccessResult("Has cerrado la sesión.", failed = false))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                sessionLeft = true
            } finally {
                signingOut = false
            }
        }
    }

    internal fun acceptAccount() {
        awaitingResult = true
        scope.launch { sync.acceptAccount() }
    }

    internal fun syncNow() {
        awaitingResult = true
        sync.syncNow()
    }

    internal fun resultRead() {
        awaitingResult = false
    }

    /** Whether a change of the notice is read aloud. The clock and the automatic attempts change it too often. */
    internal fun announces(status: SyncStatus): Boolean = awaitingResult || when (status) {
        SyncStatus.SignedOut, is SyncStatus.Ready, SyncStatus.Working -> false
        SyncStatus.Offline, SyncStatus.Expired, SyncStatus.UpdateRequired, is SyncStatus.TooLong -> true
    }

    /** Shows the failure of a sign-in finished after a restart, only once. */
    internal fun showUnseenFailure() {
        if (!sync.signInFailed.value) return
        show(AccessResult(SIGN_IN_FAILED))
        sync.forgetSignInFailure()
    }

    private fun show(result: AccessResult?) {
        reader = null
        this.result = result
    }

    /** The [result] for [screen]: another one, opened later, does not show again what was already read. */
    internal fun resultFor(screen: Long): AccessResult? = result?.takeIf { reader == null || reader == screen }

    internal fun resultShown(screen: Long) {
        if (reader == null) reader = screen
    }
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
    // The same after rotating the screen, but not when it is opened again, however it was closed.
    val screen = rememberSaveable { Random.nextLong() }
    val result = access.resultFor(screen)
    LaunchedEffect(result) { if (result != null) access.resultShown(screen) }
    val settled = access.awaitingResult && !access.signingIn && status != SyncStatus.Working
    LaunchedEffect(status, settled) {
        if (settled) {
            delay(NOTICE_REFRESH)
            access.resultRead()
        }
    }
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
            val read = if (access.announces(status)) announced else Modifier
            if (account.email.isNotBlank()) NotebookText(account.email, if (access.awaitingResult) announced else Modifier)
            val problem = status == SyncStatus.Expired || status == SyncStatus.UpdateRequired || status is SyncStatus.TooLong
            syncNotice(status, now)?.let {
                NotebookText(it, read, color = if (problem) notebookColors.danger else notebookColors.secondary)
            }
        }
        result?.let {
            NotebookText(it.text, announced, color = if (it.failed) notebookColors.danger else notebookColors.secondary)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val enabled = !access.signingOut
            val entering = account == null || !confirming && status == SyncStatus.Expired
            if (entering && access.signingIn) NotebookButton("Esperando al navegador…", {}, announced, enabled = false)
            if (account != null && confirming) {
                // Apart from the others, so that it never has the focus of the earlier one: a second Enter would accept.
                NotebookButton("Continuar", access::acceptAccount, enabled = enabled)
            } else {
                // A single button that changes, so that it keeps the keyboard focus.
                val (label, action, style) = when {
                    entering && access.signingIn -> Triple("Volver a intentar", access::signIn, ActionStyle.Secondary)
                    entering -> Triple("Entrar con Google", access::signIn, ActionStyle.Primary)
                    else -> Triple("Sincronizar ahora", access::syncNow, ActionStyle.Secondary)
                }
                NotebookButton(label, action, enabled = enabled, style = style)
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
