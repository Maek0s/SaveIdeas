package com.maek0s.saveideas.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SyncStatus
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val PULL_HEIGHT = 56.dp

/** The list moves less than the finger, so that it is not pulled by accident. */
private const val RESISTANCE = 0.5f

/** How long the result stays on screen. */
private const val RESULT_SHOWN = 1_500L

/** After this the list closes, although the synchronization goes on. */
private const val LONGEST_WAIT = 30_000L

/**
 * Lets [content], a list, be pulled down from its top to synchronize. Without an account that can synchronize, it is
 * the list alone. [onPull] is for what else has to be brought up to date.
 */
@Composable
internal fun PullToSync(access: SyncAccess?, onPull: () -> Unit = {}, content: @Composable () -> Unit) {
    val sync = access?.sync
    val user = sync?.account?.user?.collectAsState()?.value
    val confirming = sync?.confirmAccount?.collectAsState()?.value == true
    val expired = sync?.status?.collectAsState()?.value == SyncStatus.Expired
    val scope = rememberCoroutineScope()
    val pulled by rememberUpdatedState(onPull)
    val height = with(LocalDensity.current) { PULL_HEIGHT.toPx() }
    val pull = remember(sync, height) { sync?.let { PullState(it, scope, height) { pulled() } } }
    // The same tree with and without an account, so that the list is not made again when it changes.
    val enabled = pull != null && user != null && !confirming && !expired
    SideEffect { pull?.enabled = enabled }
    Box(
        Modifier.fillMaxSize().clipToBounds().then(if (pull == null) Modifier else Modifier.nestedScroll(pull)),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (pull != null && pull.offset > 0f) {
            Box(
                Modifier.offset { IntOffset(0, (pull.offset - height).roundToInt()) }.fillMaxWidth().height(PULL_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                NotebookText(
                    pull.notice,
                    if (pull.running) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    role = TextRole.Small, color = notebookColors.secondary, maxLines = 2,
                )
            }
        }
        Box(
            Modifier.fillMaxSize().offset { IntOffset(0, pull?.offset?.roundToInt() ?: 0) },
            contentAlignment = Alignment.TopCenter,
        ) { content() }
    }
}

@Stable
private class PullState(
    private val sync: NotebookSync,
    private val scope: CoroutineScope,
    private val height: Float,
    private val onPull: () -> Unit,
) : NestedScrollConnection {
    var enabled = false
    var offset by mutableFloatStateOf(0f)
        private set
    var running by mutableStateOf(false)
        private set
    private var result by mutableStateOf<String?>(null)
    private var closing: Job? = null

    val notice: String
        get() = when {
            running -> result ?: "Sincronizando…"
            offset >= height -> "Suelta para sincronizar"
            else -> "Desliza para sincronizar"
        }

    /** Pushing the list up again takes the pull back before it moves. */
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (running || offset == 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        closing?.cancel()
        val taken = available.y.coerceAtLeast(-offset)
        offset += taken
        return Offset(0f, taken)
    }

    /** Only what the list leaves, that is, when it is at its top. */
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!enabled || running || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        closing?.cancel()
        offset = (offset + available.y * RESISTANCE).coerceAtMost(height * 1.5f)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (running || offset == 0f) return Velocity.Zero
        if (enabled && offset >= height) synchronize() else closing = scope.launch { moveTo(0f) }
        return available
    }

    private fun synchronize() {
        running = true
        result = null
        onPull()
        scope.launch {
            try {
                val before = sync.status.value
                sync.syncNow()
                moveTo(height)
                var worked = false
                val after = withTimeoutOrNull(LONGEST_WAIT) {
                    sync.status.first {
                        if (it == SyncStatus.Working) worked = true
                        it != SyncStatus.Working && (worked || it != before)
                    }
                }
                result = after?.let { syncNotice(it, currentMillis()) }
                if (result != null) delay(RESULT_SHOWN)
                moveTo(0f)
            } finally {
                offset = 0f
                running = false
            }
        }
    }

    private suspend fun moveTo(target: Float) = animate(offset, target) { value, _ -> offset = value }
}
